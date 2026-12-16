"""Real waveform tests for `compute_acoustic_studio_score` and studio-quality anchor ranking."""

from __future__ import annotations

import array
import math
import subprocess
import wave
from pathlib import Path

from ops.pronunciation_ingest.audio_dsp import condition_audio_file, condition_candidate
from ops.pronunciation_ingest.catalog import merge_catalog
from ops.pronunciation_ingest.cli import run_build_pipeline
from ops.pronunciation_ingest.dsp_cache import (
    compute_audio_cache_key,
    load_conditioned_cache,
)
from ops.pronunciation_ingest.freq_ranker import SurfaceFrequencyRanker
from ops.pronunciation_ingest.license_policy import LicenseId
from ops.pronunciation_ingest.models import AudioCandidate, ClipFlags, ConditionedClip
from ops.pronunciation_ingest.selector import select_pack_terms
from ops.pronunciation_ingest.sources import (
    COMMONS_STUDIO_SOURCE_ID,
    plan_studio_language_gaps,
)
from ops.pronunciation_ingest.zipf_metrics import compute_cdn_zipf_report


def write_calibrated_wav(
    path: Path,
    *,
    f0_hz: float = 155.0,
    amp: float = 0.25,
    noise_amp: float = 0.0004,
    hf_amp: float = 0.11,
    air_amp: float = 0.07,
    hot_clip: bool = False,
    reverb_amp: float = 0.0,
    digital_zero_silence: bool = False,
    speech_ms: int = 500,
) -> Path:
    """Synthesize real 48 kHz mono PCM16 WAV with controllable studio defects."""
    sr = 48000
    lead_n = int(sr * 0.25)
    speech_n = int(sr * speech_ms / 1000)
    tail_n = int(sr * 0.30)
    samples = array.array("h")
    seed = 777123
    for i in range(lead_n + speech_n + tail_n):
        seed = (1103515245 * seed + 12345) & 0x7FFFFFFF
        val = (
            0.0
            if (digital_zero_silence and not (lead_n <= i < lead_n + speech_n))
            else ((seed / 0x7FFFFFFF) * 2.0 - 1.0) * noise_amp
        )
        t = i / float(sr)
        if lead_n <= i < lead_n + speech_n:
            u = (i - lead_n) / max(1.0, float(speech_n - 1))
            env = math.sin(math.pi * u) ** 0.35
            sig = (
                0.55 * math.sin(2.0 * math.pi * f0_hz * t)
                + 0.28 * math.sin(2.0 * math.pi * 2.0 * f0_hz * t)
                + 0.14 * math.sin(2.0 * math.pi * 6.0 * f0_hz * t)
                + hf_amp
                * (
                    math.sin(2.0 * math.pi * 3200.0 * t)
                    + math.sin(2.0 * math.pi * 5400.0 * t)
                )
                + air_amp
                * (
                    math.sin(2.0 * math.pi * 9200.0 * t)
                    + math.sin(2.0 * math.pi * 10800.0 * t)
                )
            )
            val += amp * env * sig
        elif i >= lead_n + speech_n and reverb_amp > 0.0:
            dt = (i - (lead_n + speech_n)) / float(sr)
            val += (
                reverb_amp * math.exp(-dt * 4.0) * math.sin(2.0 * math.pi * 310.0 * t)
            )
        if hot_clip:
            val *= 8.5
        clamped = max(-1.0, min(1.0, val))
        samples.append(max(-32768, min(32767, int(round(clamped * 32767.0)))))
    path.parent.mkdir(parents=True, exist_ok=True)
    with wave.open(str(path), "wb") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(sr)
        wf.writeframes(samples.tobytes())
    return path


def _make_candidate(
    lang: str,
    word: str,
    *,
    speaker: str,
    source_id: str,
    wav_path: Path,
    is_studio: bool = True,
    is_cv_extracted: bool = False,
) -> AudioCandidate:
    return AudioCandidate(
        lang=lang,
        display_text=word,
        canonical_key=word,
        speaker_name=speaker,
        source_id=source_id,
        raw_license="CC-BY-SA-4.0",
        source_url=f"https://commons.wikimedia.org/wiki/File:{speaker}-{word}.wav",
        base_url="https://commons.wikimedia.org/wiki/File:",
        slug=f"{source_id}-{speaker}-{word}.wav",
        local_audio_path=wav_path,
        region_tag=f"{lang}-MX" if lang == "es" else lang,
        is_studio=is_studio,
        is_cv_extracted=is_cv_extracted,
    )


def test_acoustic_studio_score_outranks_clipped_muffled_muddy_and_drives_anchor(
    tmp_path: Path,
) -> None:
    """Clean full-bandwidth studio waveform outranks clipped/muffled/muddy & wins anchor."""
    cache_dir = tmp_path / "dsp_cache"
    clean_wav = write_calibrated_wav(tmp_path / "clean_studio.wav")
    clipped_wav = write_calibrated_wav(tmp_path / "hot_clipped.wav", hot_clip=True)
    muffled_wav = write_calibrated_wav(tmp_path / "narrowband_muffled.wav", hf_amp=0.0)
    muddy_wav = write_calibrated_wav(tmp_path / "muddy_reverb.wav", reverb_amp=0.06)
    noisy_wav = write_calibrated_wav(tmp_path / "noisy_mic.wav", noise_amp=0.025)

    res_clean = condition_audio_file(clean_wav, cache_dir=cache_dir)
    res_clipped = condition_audio_file(clipped_wav, cache_dir=cache_dir)
    res_muffled = condition_audio_file(muffled_wav, cache_dir=cache_dir)
    res_muddy = condition_audio_file(muddy_wav, cache_dir=cache_dir)
    res_noisy = condition_audio_file(noisy_wav, cache_dir=cache_dir)

    assert res_clean.acoustic_studio_score >= 0.92
    assert res_clipped.acoustic_studio_score <= 0.35
    assert res_clean.acoustic_studio_score > res_muffled.acoustic_studio_score + 0.15
    assert res_clean.acoustic_studio_score > res_muddy.acoustic_studio_score + 0.10
    assert res_clean.acoustic_studio_score > res_noisy.acoustic_studio_score + 0.25

    # Verify v3 DSP disk cache persists exact acoustic_studio_score.
    cache_key = compute_audio_cache_key(
        clean_wav,
        bitrate="20k",
        min_duration_ms=150,
        max_duration_ms=6000,
        min_rms_dbfs=-45.0,
        min_snr_db=6.0,
    )
    cached = load_conditioned_cache(cache_dir, cache_key, expected_bitrate="20k")
    assert cached is not None
    assert cached.acoustic_studio_score == res_clean.acoustic_studio_score

    # Prolific clipped laptop speaker (16 words) MUST NOT hijack anchor from clean studio (4 words).
    studio_words = ["hola", "gracias", "agua", "casa"]
    bad_words = [
        "hola",
        "gracias",
        "agua",
        "casa",
        "tiempo",
        "amigo",
        "comida",
        "hoy",
        "bien",
        "mucho",
        "quiero",
        "puedo",
        "estoy",
        "tengo",
        "voy",
        "vamos",
    ]
    clips: list[ConditionedClip] = []
    for w in studio_words:
        clips.append(
            condition_candidate(
                _make_candidate(
                    "es",
                    w,
                    speaker="StudioPro",
                    source_id=COMMONS_STUDIO_SOURCE_ID,
                    wav_path=clean_wav,
                ),
                license_id=int(LicenseId.CC_BY_SA_4_0),
                audio_path=clean_wav,
                cache_dir=cache_dir,
            )
        )
    for w in bad_words:
        clips.append(
            condition_candidate(
                _make_candidate(
                    "es",
                    w,
                    speaker="HotClipLaptop",
                    source_id="lingualibre",
                    wav_path=clipped_wav,
                    is_studio=False,
                ),
                license_id=int(LicenseId.CC_BY_SA_4_0),
                audio_path=clipped_wav,
                cache_dir=cache_dir,
            )
        )
    # Clean studio vs muffled studio vs cv_extracted on shared word "café".
    for spk, src, wav, is_st, is_cv, lic in [
        (
            "MuffledSpk",
            COMMONS_STUDIO_SOURCE_ID,
            muffled_wav,
            True,
            False,
            LicenseId.CC_BY_SA_4_0,
        ),
        (
            "CrispStudio",
            COMMONS_STUDIO_SOURCE_ID,
            clean_wav,
            True,
            False,
            LicenseId.CC_BY_SA_4_0,
        ),
        ("CVAlign", "cv_extracted", clean_wav, False, True, LicenseId.CC0_1_0),
    ]:
        clips.append(
            condition_candidate(
                _make_candidate(
                    "es",
                    "café",
                    speaker=spk,
                    source_id=src,
                    wav_path=wav,
                    is_studio=is_st,
                    is_cv_extracted=is_cv,
                ),
                license_id=int(lic),
                audio_path=wav,
                cache_dir=cache_dir,
            )
        )

    ranker = SurfaceFrequencyRanker("es", use_wordfreq=False)
    sel = select_pack_terms("es", clips, ranker, max_core_terms=50)
    assert sel.anchor_speaker_key is not None
    assert "studiopro" in sel.anchor_speaker_key

    by_key = {t.canonical_key: t for t in sel.core_terms}
    assert by_key["café"].clips[0].speaker_name == "CrispStudio"
    assert ClipFlags.STUDIO in by_key["café"].clips[0].clip_flags
    assert ClipFlags.CV_EXTRACTED not in by_key["café"].clips[0].clip_flags


def test_fullband_48k_outranks_7500hz_brickwall_digital_zero_gated_fake_100db_snr(
    tmp_path: Path,
) -> None:
    """True 48 kHz fullband speech crushes a 7.5 kHz WebRTC brickwall + digital-zero mic."""
    fullband_wav = write_calibrated_wav(
        tmp_path / "fullband_studio.wav", noise_amp=0.0007, hf_amp=0.11, air_amp=0.07
    )
    # Build a 7.5 kHz brickwall-filtered + digital-zero-gated (fake ~100 dB SNR!) mic clip:
    # resample through 15 kHz (hard 7.5 kHz brickwall!) back to 48 kHz, then zero outer silence.
    pre_bw = write_calibrated_wav(
        tmp_path / "pre_bw.wav", noise_amp=0.0001, hf_amp=0.11, air_amp=0.07
    )
    bw_tmp = tmp_path / "bw_15k.wav"
    subprocess.run(
        [
            "ffmpeg",
            "-hide_banner",
            "-nostdin",
            "-y",
            "-i",
            str(pre_bw),
            "-af",
            "aresample=15000,aresample=48000",
            "-ac",
            "1",
            "-ar",
            "48000",
            "-c:a",
            "pcm_s16le",
            str(bw_tmp),
        ],
        check=True,
        capture_output=True,
    )
    # Hard WebRTC digital-zero gate outer 250 ms lead & 300 ms tail -> ~50% exact zeros & >90 dB SNR!
    with wave.open(str(bw_tmp), "rb") as wf:
        arr = array.array("h")
        arr.frombytes(wf.readframes(wf.getnframes()))
    sr = 48000
    for i in range(int(sr * 0.23)):
        arr[i] = 0
    for i in range(int(sr * 0.77), len(arr)):
        arr[i] = 0
    webrtc_wav = tmp_path / "webrtc_crushed.wav"
    with wave.open(str(webrtc_wav), "wb") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(sr)
        wf.writeframes(arr.tobytes())

    res_full = condition_audio_file(fullband_wav)
    res_webrtc = condition_audio_file(webrtc_wav)

    assert res_webrtc.snr_db > 65.0  # Fake huge SNR from digital zeros!
    assert res_full.acoustic_studio_score >= 0.88
    assert res_webrtc.acoustic_studio_score < 0.50
    assert res_full.acoustic_studio_score > res_webrtc.acoustic_studio_score + 0.40

    # Verify crushed WebRTC isolated upload (< 0.55) is demoted below clean fullband Tier-A cv_extracted!
    crushed_clip = condition_candidate(
        _make_candidate(
            "es",
            "estoy",
            speaker="Precision27",
            source_id=COMMONS_STUDIO_SOURCE_ID,
            wav_path=webrtc_wav,
        ),
        license_id=int(LicenseId.CC_BY_SA_4_0),
        audio_path=webrtc_wav,
    )
    clean_cv_clip = condition_candidate(
        _make_candidate(
            "es",
            "estoy",
            speaker="CVTierA",
            source_id="cv_extracted",
            wav_path=fullband_wav,
            is_studio=False,
            is_cv_extracted=True,
        ),
        license_id=int(LicenseId.CC0_1_0),
        audio_path=fullband_wav,
    )
    sel = select_pack_terms(
        "es",
        [crushed_clip, clean_cv_clip],
        SurfaceFrequencyRanker("es", use_wordfreq=False),
        max_core_terms=10,
    )
    assert sel.core_terms[0].clips[0].speaker_name == "CVTierA"

    # Verify Top-2,000 missing head words plan `max_clips == 2` distinct candidate speakers!
    freq_file = tmp_path / "es_50k.txt"
    freq_file.write_text("de 900000\n", encoding="utf-8")
    plan = plan_studio_language_gaps(
        "es",
        titles=[
            "File:LL-Q1321 (spa)-Precision27-de.wav",
            "File:LL-Q1321 (spa)-Rodrigo5260-de.wav",
        ],
        wikipa_covered=set(),
        ranker=SurfaceFrequencyRanker(
            "es", frequency_files=[freq_file], use_wordfreq=False
        ),
    )
    assert plan.top_freq_targets[0]["max_clips"] == 2
    assert len(plan.top_freq_targets[0]["backups"]) >= 1

    # Verify explicit 4-bucket studio-vs-non-studio quality breakdown in build + zipf-report + merge-catalog!
    fw_dir = tmp_path / "freqwords"
    fw_dir.mkdir()
    fw_es = fw_dir / "es_50k.txt"
    fw_es.write_text(
        "hola 500000\nestoy 250000\ntengo 150000\nraro 100000\n", encoding="utf-8"
    )
    build_dir = tmp_path / "build_q"
    cands = [
        _make_candidate(
            "es",
            "hola",
            speaker="StudioPro",
            source_id=COMMONS_STUDIO_SOURCE_ID,
            wav_path=fullband_wav,
        ),
        _make_candidate(
            "es",
            "estoy",
            speaker="Precision27",
            source_id=COMMONS_STUDIO_SOURCE_ID,
            wav_path=webrtc_wav,
        ),
        _make_candidate(
            "es",
            "tengo",
            speaker="CVFullband",
            source_id="cv_extracted",
            wav_path=fullband_wav,
            is_studio=False,
            is_cv_extracted=True,
        ),
        _make_candidate(
            "es",
            "raro",
            speaker="CVCrushed",
            source_id="cv_extracted",
            wav_path=webrtc_wav,
            is_studio=False,
            is_cv_extracted=True,
        ),
    ]
    build_rep = run_build_pipeline(
        lang="es",
        candidates=cands,
        output_dir=build_dir,
        frequency_files=[fw_es],
        workers=1,
    )
    qb = build_rep["quality_breakdown"]
    assert isinstance(qb, dict)
    assert qb["counts"] == {
        "isolated_fullband_studio": 1,
        "isolated_non_studio": 1,
        "extracted_fullband": 1,
        "extracted_non_studio": 1,
    }
    assert qb["top_1000_zipf_mass_pct"]["isolated_fullband_studio"] == 50.0
    assert qb["top_1000_zipf_mass_pct"]["isolated_non_studio"] == 25.0
    assert qb["top_1000_zipf_mass_pct"]["extracted_fullband"] == 15.0
    assert qb["top_1000_zipf_mass_pct"]["extracted_non_studio"] == 10.0
    assert qb["top_1000_zipf_mass_pct"]["non_studio_total"] == 50.0

    # Merge into a clean CDN dir and verify quality report propagates into zipf-coverage-report.json!
    merged_dir = tmp_path / "merged_cdn"
    merge_catalog([build_dir], merged_dir, copy_assets=True, freqwords_dir=fw_dir)
    zrep = compute_cdn_zipf_report(merged_dir, freqwords_dir=fw_dir)
    assert zrep["summary"]["languages_with_quality_report"] == 1  # type: ignore[index]
    assert (
        zrep["summary"]["mean_top_1000_isolated_fullband_studio_mass_pct"] == 50.0  # type: ignore[index]
    )
    assert zrep["summary"]["mean_top_1000_non_studio_mass_pct"] == 50.0  # type: ignore[index]
    assert zrep["languages"]["es"]["quality_breakdown"]["counts"] == qb["counts"]  # type: ignore[index]
