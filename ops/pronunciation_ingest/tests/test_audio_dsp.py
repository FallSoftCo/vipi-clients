"""Real ffmpeg DSP & 20 kbps Ogg Opus encoding tests (zero mocked subprocesses!)."""

from __future__ import annotations

import json
import subprocess
from pathlib import Path

import pytest

from ops.pronunciation_ingest.audio_dsp import (
    AudioQualityError,
    condition_audio_file,
    validate_ogg_opus_bytes,
)
from ops.pronunciation_ingest.tests.conftest import write_speech_like_wav


def _ffprobe_json(path: Path) -> dict[str, object]:
    proc = subprocess.run(
        [
            "ffprobe",
            "-v",
            "error",
            "-show_format",
            "-show_streams",
            "-of",
            "json",
            str(path),
        ],
        capture_output=True,
        text=True,
        check=True,
    )
    return json.loads(proc.stdout)


def test_real_ffmpeg_dsp_trim_loudnorm_opus_and_metadata_strip(tmp_path: Path) -> None:
    raw_wav = write_speech_like_wav(
        tmp_path / "raw_male.wav",
        f0_hz=125.0,
        speech_ms=720,
        lead_silence_ms=400,
        tail_silence_ms=450,
        amplitude=0.12,
        noise_amp=0.0008,
        rumble_40hz_amp=0.05,  # Should be attenuated by 80 Hz HPF!
    )
    # Re-mux with injected metadata tags to prove `-map_metadata -1` strips them!
    tagged_ogg = tmp_path / "tagged_input.ogg"
    subprocess.run(
        [
            "ffmpeg",
            "-hide_banner",
            "-nostdin",
            "-y",
            "-i",
            str(raw_wav),
            "-metadata",
            "artist=SECRET_DEVICE_ID",
            "-metadata",
            "comment=PII_LEAK_TEST",
            "-c:a",
            "libvorbis",
            str(tagged_ogg),
        ],
        check=True,
        capture_output=True,
    )

    result = condition_audio_file(tagged_ogg)
    validate_ogg_opus_bytes(result.opus_bytes)

    # Confirm compact 20 kbps VBR Opus footprint (~1.5 - 4.5 KB for ~0.78 s clip).
    assert 800 <= len(result.opus_bytes) <= 6000
    # Confirm leading/trailing 850 ms of dead silence was trimmed down close to ~780 ms!
    assert 650 <= result.duration_ms <= 950
    assert result.speech_start_ms <= 40
    assert result.speech_end_ms <= result.duration_ms
    # Confirm EBU R128 loudness normalized near -16.0 LUFS.
    assert -18.5 <= result.lufs <= -13.5
    # Confirm male F0 (~125 Hz) accurately detected.
    assert 105.0 <= result.f0_median_hz <= 145.0
    # Confirm injected metadata stripped from final Ogg Opus bytes!
    assert b"SECRET_DEVICE_ID" not in result.opus_bytes
    assert b"PII_LEAK_TEST" not in result.opus_bytes

    # Independent ffprobe verification of standalone Ogg Opus stream.
    out_path = tmp_path / "verified.opus"
    out_path.write_bytes(result.opus_bytes)
    probe = _ffprobe_json(out_path)
    streams = probe["streams"]
    assert isinstance(streams, list) and len(streams) == 1
    assert streams[0]["codec_name"] == "opus"
    assert int(streams[0]["channels"]) == 1
    assert str(streams[0]["sample_rate"]) == "48000"


def test_f0_distinguishes_female_vs_male_voice(tmp_path: Path) -> None:
    female_wav = write_speech_like_wav(
        tmp_path / "female.wav", f0_hz=220.0, speech_ms=650
    )
    res = condition_audio_file(female_wav)
    assert 195.0 <= res.f0_median_hz <= 245.0


def test_quality_gate_rejects_silence_too_short_too_long_and_low_snr(
    tmp_path: Path,
) -> None:
    silent = write_speech_like_wav(
        tmp_path / "silent.wav", amplitude=0.0, noise_amp=0.0, speech_ms=500
    )
    with pytest.raises(AudioQualityError, match="silent"):
        condition_audio_file(silent)

    too_short = write_speech_like_wav(
        tmp_path / "short.wav", speech_ms=60, lead_silence_ms=20, tail_silence_ms=20
    )
    with pytest.raises(AudioQualityError, match="too short"):
        condition_audio_file(too_short)

    too_long = write_speech_like_wav(
        tmp_path / "long.wav", speech_ms=6500, lead_silence_ms=100, tail_silence_ms=100
    )
    with pytest.raises(AudioQualityError, match="exceeds cap"):
        condition_audio_file(too_long)

    noisy = write_speech_like_wav(
        tmp_path / "noisy.wav",
        speech_ms=600,
        lead_silence_ms=300,
        tail_silence_ms=300,
        amplitude=0.08,
        noise_amp=0.12,  # Speech buried in loud broadband noise!
    )
    with pytest.raises(AudioQualityError, match="SNR"):
        condition_audio_file(noisy)
