"""Real waveform tests for `compute_acoustic_studio_score` and studio-quality anchor ranking."""

from __future__ import annotations

import array
import math
import wave
from pathlib import Path

from ops.pronunciation_ingest.audio_dsp import condition_audio_file, condition_candidate
from ops.pronunciation_ingest.dsp_cache import (
    compute_audio_cache_key,
    load_conditioned_cache,
)
from ops.pronunciation_ingest.freq_ranker import SurfaceFrequencyRanker
from ops.pronunciation_ingest.license_policy import LicenseId
from ops.pronunciation_ingest.models import AudioCandidate, ClipFlags, ConditionedClip
from ops.pronunciation_ingest.selector import select_pack_terms
from ops.pronunciation_ingest.sources import COMMONS_STUDIO_SOURCE_ID


def write_calibrated_wav(
    path: Path,
    *,
    f0_hz: float = 155.0,
    amp: float = 0.25,
    noise_amp: float = 0.0004,
    hf_amp: float = 0.11,
    hot_clip: bool = False,
    reverb_amp: float = 0.0,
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
        val = ((seed / 0x7FFFFFFF) * 2.0 - 1.0) * noise_amp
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
